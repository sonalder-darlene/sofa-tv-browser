package app.sofabrowser.adblock

import jp.hazuki.yuzubrowser.adblock.core.ContentRequest
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.zip.GZIPInputStream

/**
 * A differential run of the filter engine, for any change to it: run it on the old engine and on the new one, then
 * compare the two output files. Skipped unless the environment variable SOFA_MATCHER_DIFF names a folder with:
 * - `lists/`: filter lists (`.txt` or `.txt.gz`), all compiled into one rule set as the app does;
 * - `urls.txt`: one address per line. When it is missing, it is generated from the lists' rules (each rule's host
 *   and path with subdomains, country domains, longer names, ports, query strings and upper case), so that both
 *   runs read the same file.
 *
 * Every address goes through [RuleSet.blocks] for six request types, from its own site and from another one,
 * [RuleSet.blocksPopup] and [RuleSet.blocksPage]. Each call gets 100 ms; a slower one is written as T and
 * interrupted. An old engine that can loop forever runs much faster with its loop instrumented to throw an
 * exception with the message [NO_PROGRESS] once it has run far longer than any match needs: that is written as T too. Output: `out/$SOFA_MATCHER_DIFF_LABEL.tsv`, the address, a tab and one character per call
 * (1 blocked, 0 not, T too slow, E exception), in the order of [CALLS].
 *
 *     SOFA_MATCHER_DIFF=/path SOFA_MATCHER_DIFF_LABEL=new ./gradlew testStandardDebugUnitTest --tests '*MatcherDiffRun*'
 */
class MatcherDiffRun {

    @Test
    fun run() {
        val dir = System.getenv("SOFA_MATCHER_DIFF")?.let(::File)
        assumeTrue(dir != null && dir.isDirectory)
        dir!!
        val label = System.getenv("SOFA_MATCHER_DIFF_LABEL") ?: "run"
        val listFiles = File(dir, "lists").listFiles()!!.filter { it.isFile }.sortedBy { it.name }
        val builder = RuleSet.Builder()
        listFiles.forEach { f ->
            val input = if (f.name.endsWith(".gz")) GZIPInputStream(f.inputStream()) else f.inputStream()
            builder.add(input.bufferedReader().use(CompiledList::parse))
        }
        val set = builder.build()
        val urlFile = File(dir, "urls.txt")
        if (!urlFile.exists()) urlFile.writeText(corpus(listFiles).joinToString("\n", postfix = "\n"))
        val out = File(dir, "out/$label.tsv").apply { parentFile!!.mkdirs() }

        var pool = Executors.newSingleThreadExecutor(daemon)
        var slow = 0
        val started = System.nanoTime()
        out.bufferedWriter().use { w ->
            urlFile.forEachLine { line ->
                if (line.isBlank()) return@forEachLine
                val url = RequestUrl(line)
                val host = url.host
                w.write(line)
                w.write('\t'.code)
                for (call in CALLS) {
                    val future = pool.submit<Boolean> { call.run(set, url, host) }
                    val c = try {
                        if (future.get(100, TimeUnit.MILLISECONDS)) '1' else '0'
                    } catch (_: TimeoutException) {
                        future.cancel(true)
                        // An engine that never checks for interruption keeps the thread: leave it and start another.
                        pool.shutdownNow()
                        if (!pool.awaitTermination(200, TimeUnit.MILLISECONDS)) slow++
                        pool = Executors.newSingleThreadExecutor(daemon)
                        'T'
                    } catch (e: ExecutionException) {
                        // An old engine copy may be instrumented to stop a call that makes no progress at once.
                        if (e.cause?.message == NO_PROGRESS) 'T' else 'E'
                    } catch (_: Exception) {
                        'E'
                    }
                    w.write(c.code)
                }
                w.write('\n'.code)
            }
        }
        pool.shutdownNow()
        println("MatcherDiffRun $label: ${set.rules} rules from ${listFiles.size} lists, " +
            "${(System.nanoTime() - started) / 1_000_000} ms, $slow threads left running -> $out")
    }

    class Call(val name: String, val run: (RuleSet, RequestUrl, String?) -> Boolean)

    companion object {
        private const val OTHER_SITE = "news.example.org"
        /** The message of the exception an instrumented engine throws for a call that would never end. */
        const val NO_PROGRESS = "matcher-diff: no progress"
        private val TYPES = listOf(
            "script" to ContentRequest.TYPE_SCRIPT, "image" to ContentRequest.TYPE_IMAGE,
            "subdocument" to ContentRequest.TYPE_SUB_DOCUMENT, "xhr" to ContentRequest.TYPE_XHR,
            "media" to ContentRequest.TYPE_MEDIA, "other" to ContentRequest.TYPE_OTHER,
        )
        val CALLS: List<Call> = TYPES.flatMap { (name, type) ->
            listOf(
                Call("$name/own") { s, u, h -> s.blocks(u, type, h) },
                Call("$name/other") { s, u, _ -> s.blocks(u, type, OTHER_SITE) },
            )
        } + listOf(
            Call("popup") { s, u, _ -> s.blocksPopup(u, OTHER_SITE) },
            Call("page") { s, u, _ -> s.blocksPage(u) },
        )

        private val daemon = java.util.concurrent.ThreadFactory { r -> Thread(r, "matcher-diff").apply { isDaemon = true } }

        private val HOST = Regex("^\\|\\|([a-z0-9][a-z0-9.-]*[a-z0-9])", RegexOption.IGNORE_CASE)
        private val PLAIN = Regex("^(?:0\\.0\\.0\\.0\\s+|127\\.0\\.0\\.1\\s+)?([a-z0-9][a-z0-9.-]*\\.[a-z]{2,})\\s*$", RegexOption.IGNORE_CASE)

        /** Addresses made from the lists' rules, in a fixed order, without duplicates. */
        fun corpus(lists: List<File>): Collection<String> {
            val urls = LinkedHashSet<String>()
            urls += listOf(
                "https://www.example.com/", "https://example.com/index.html?utm_source=x&id=1",
                "https://cdn.example.net/js/app.min.js", "http://example.org:8080/a/b?c=d#e",
                "https://EXAMPLE.COM/Ads/Banner.GIF", "https://example.com.au/ads/", "https://a.b.c.d.example.co.uk/x",
                "https://example.com/" + "a/".repeat(500), "https://example.com/?" + "x|".repeat(2000),
                "ws://example.com/socket", "https://[2001:db8::1]/x", "https://192.168.1.1/ad.js",
            )
            var n = 0
            for (f in lists) {
                val input = if (f.name.endsWith(".gz")) GZIPInputStream(f.inputStream()) else f.inputStream()
                input.bufferedReader().useLines { lines ->
                    lines.forEach { raw ->
                        val line = raw.trim()
                        if (line.isEmpty() || line[0] == '!' || line[0] == '#' || line.startsWith("[") || "##" in line ||
                            "#@#" in line || "#?#" in line || "#$#" in line) return@forEach
                        n++
                        val plain = PLAIN.find(line)
                        if (plain != null) {
                            // Domain lists are large; a sample keeps the run short.
                            if (n % 4 == 0) {
                                val h = plain.groupValues[1].lowercase()
                                urls += "https://$h/"
                                urls += "https://sub.$h/ad.js?x=1"
                            }
                            return@forEach
                        }
                        val rule = line.removePrefix("@@").substringBefore('$')
                        val m = HOST.find(rule)
                        if (m != null) {
                            val h = m.groupValues[1].lowercase()
                            val path = pathOf(rule.substring(m.range.last + 1))
                            urls += "https://$h$path"
                            urls += "https://www.$h$path"
                            urls += "https://$h.au$path"
                            urls += "https://${h}x$path"
                            urls += "https://$h.example.com$path"
                            urls += "https://$h:8443$path?q=1&ref=$h"
                            urls += "https://${h.uppercase()}${path.uppercase()}"
                        } else if (rule.length > 3 && n % 2 == 0) {
                            urls += "https://www.example.com" + pathOf(rule.removePrefix("|").removePrefix("http://")
                                .removePrefix("https://").let { if (it.startsWith("/")) it else "/$it" })
                        }
                    }
                }
            }
            return urls
        }

        private fun pathOf(rest: String): String {
            val p = rest.removeSuffix("|").replace("*", "x").replace('^', '/').replace("|", "")
                .filter { it > ' ' && it.code < 0x7f }
            return if (p.startsWith("/") || p.startsWith(":") || p.startsWith("?")) p else "/$p"
        }
    }
}
