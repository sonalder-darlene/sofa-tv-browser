package app.sofabrowser.consent

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

class ConsentRulesTest {
    private val rules by lazy {
        ConsentRules.parse(GZIPInputStream(File("src/main/assets/autoconsent-rules.json.gz").inputStream()).bufferedReader().readText())
    }

    private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** The cases tools/update-autoconsent.sh wrote with autoconsent's own filterCompactRules. */
    @Test fun filtersLikeAutoconsent() {
        val cases = JSONArray(javaClass.getResource("/autoconsent-filter.json")!!.readText())
        assertTrue(cases.length() > 20)
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val url = c.getString("url")
            val main = c.getBoolean("mainFrame")
            val out = rules.filter(url, main)
            val what = "$url main=$main"
            assertEquals(what, c.getInt("rules"), out.rules.size)
            assertEquals(what, c.getString("names"), sha(out.rules.joinToString("\n") { it.name }))
            assertEquals(what, c.getInt("strings"), out.strings.size)
            assertEquals(what, c.getString("kept"), sha(out.strings.joinToString("\u0000")))
        }
    }

    @Test fun someCasesHaveSiteRules() {
        val cases = JSONArray(javaClass.getResource("/autoconsent-filter.json")!!.readText())
        val generic = rules.filter("https://www.example.com/", true).rules.size
        val withSiteRules = (0 until cases.length()).map { cases.getJSONObject(it) }
            .count { it.getBoolean("mainFrame") && it.getInt("rules") > generic }
        assertTrue("only $withSiteRules cases reach a site rule", withSiteRules >= 10)
    }

    /** Every answer is JSON the engine reads, and keeps every string its rules use. */
    @Test fun answersKeepTheStringsTheirRulesUse() {
        val cases = JSONArray(javaClass.getResource("/autoconsent-filter.json")!!.readText())
        val answers = (0 until cases.length()).map { cases.getJSONObject(it) }.map { c ->
            val url = c.getString("url")
            val main = c.getBoolean("mainFrame")
            Triple(url, main, rules.forFrame(url, main))
        } + Triple("https://www.example.com/", true, rules.forKeys(rules.keys.indices.toList()))
        for ((url, main, answer) in answers) {
            val json = JSONObject(answer)
            assertEquals(1, json.getInt("v"))
            val s = json.getJSONArray("s")
            val sent = names(answer)
            // The same rules as autoconsent would send, looked up for their string ids.
            val all = rules.filter(url, main).rules + rules.filter("https://www.example.com/", true).rules
            for (r in all.filter { it.name in sent }.distinctBy { it.name }) for (id in r.stringIds) {
                assertTrue("$url ${r.name} string $id", id < s.length() && s.getString(id).isNotEmpty())
            }
        }
    }

    @Test fun pagesWithoutSiteRulesShareOneAnswer() {
        assertSame(rules.forFrame("https://a.example/", true), rules.forFrame("https://b.example/x", true))
    }

    private fun names(json: String): Set<String> {
        val r = JSONObject(json).getJSONArray("r")
        return (0 until r.length()).mapTo(HashSet()) { r.getJSONArray(it).getString(1) }
    }

    /** What a page gets at its start plus what every key brings in is exactly autoconsent's own choice. */
    @Test fun twoStepsAddUpToAutoconsentsChoice() {
        val cases = JSONArray(javaClass.getResource("/autoconsent-filter.json")!!.readText())
        val everyKey = rules.forKeys(rules.keys.indices.toList())
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val url = c.getString("url")
            val main = c.getBoolean("mainFrame")
            val whole = rules.filter(url, main).rules.mapTo(HashSet()) { it.name }
            val start = names(rules.forFrame(url, main))
            if (!main) { assertEquals(url, whole, start); continue }
            assertEquals(url, whole, start + names(everyKey))
            assertTrue(url, start.intersect(names(everyKey)).isEmpty())
        }
    }

    @Test fun mostGenericRulesWaitForTheirElement() {
        val start = rules.forFrame("https://www.example.com/", true)
        assertTrue("${names(start).size} rules at start", names(start).size < 20)
        assertTrue("${start.length} chars at start", start.length < 100_000)
        assertTrue("${rules.keys.size} keys", rules.keys.size > 700)
        assertTrue(rules.keys.none { it.isBlank() || it.startsWith("xpath/") })
    }

    @Test fun keysOnlyFromStepsThatNeedTheElement() {
        val s = JSONArray(listOf("#a", "xpath///div", " "))
        val none = emptyList<String>()
        fun rule(vararg steps: String) = JSONArray("[3,\"r\",2,\"\",22,[],[${steps.joinToString(",")}],[],[],[],{}]")
        assertEquals(listOf("#a"), ConsentRules.keysOf(rule("{\"e\":0}"), s))
        assertEquals(listOf("#a"), ConsentRules.keysOf(rule("{\"v\":0}"), s))
        assertEquals(listOf("#a"), ConsentRules.keysOf(rule("{\"v\":0,\"check\":\"any\"}", "{\"e\":1}"), s))
        assertEquals(none, ConsentRules.keysOf(rule("{\"v\":0,\"check\":\"none\"}"), s))
        assertEquals(none, ConsentRules.keysOf(rule("{\"e\":0,\"negated\":true}"), s))
        assertEquals(none, ConsentRules.keysOf(rule("{\"e\":0,\"optional\":true}"), s))
        assertEquals(none, ConsentRules.keysOf(rule("{\"e\":1}"), s))
        assertEquals(none, ConsentRules.keysOf(rule("{\"e\":2}"), s))
        assertEquals(none, ConsentRules.keysOf(rule("{\"e\":9}"), s))
        assertEquals(listOf("#host"), ConsentRules.keysOf(rule("{\"exists\":[\"#host\",\"button\"]}"), s))
        assertEquals(listOf("#host"), ConsentRules.keysOf(rule("{\"visible\":[\"#host\",\"div\"]}"), s))
        assertEquals(none, ConsentRules.keysOf(rule("{\"exists\":[\"xpath///div\",\"b\"]}"), s))
        assertEquals(none, ConsentRules.keysOf(rule("{\"exists\":[\"#host\"],\"negated\":true}"), s))
        assertEquals(listOf("#a"), ConsentRules.keysOf(rule("{\"any\":[{\"e\":0}]}"), s))
        assertEquals(listOf("#a", "#host"), ConsentRules.keysOf(rule("{\"any\":[{\"e\":0},{\"exists\":[\"#host\",\"b\"]},{\"v\":0}]}"), s))
        // One alternative that can pass without an element: the rule starts at once.
        assertEquals(none, ConsentRules.keysOf(rule("{\"any\":[{\"e\":0},{\"e\":1}]}"), s))
        assertEquals(none, ConsentRules.keysOf(rule("{\"any\":[]}"), s))
        assertEquals(none, ConsentRules.keysOf(rule(), s))
    }

    @Test fun anchorsAreNamesTheElementMustHave() {
        fun a(selector: String) = ConsentRules.anchorsOf(selector)
        val none = emptyList<String>()
        assertEquals(listOf("#a"), a("#a .b"))
        assertEquals(listOf(".bar"), a("div.bar > a[href]"))
        assertEquals(listOf("#box"), a("div#box.show"))
        assertEquals(listOf("cookie-banner"), a("Cookie-Banner > button"))
        assertEquals(listOf(".x-y"), a("cookie-banner .x-y"))
        assertEquals(listOf(".b"), a("div:not(#a) .b"))
        assertEquals(listOf(".y"), a("[href=\"#x\"] .y"))
        assertEquals(listOf("#Über-uns"), a("#Über-uns"))
        assertEquals(listOf("#a", ".b"), a("#a, .b"))
        assertEquals(listOf("#a"), a("#a button, #a a"))
        // One alternative without a name: the page runs the selector.
        assertEquals(none, a("#a, [data-x]"))
        assertEquals(none, a(":is(#a, #b) button"))
        assertEquals(none, a("button"))
        assertEquals(none, a("dialog[open]"))
        // Selectors read whole or not at all.
        assertEquals(none, a("a[href^=\"x\""))
        assertEquals(none, a("#a\\:b"))
        assertEquals(none, a("svg|a.b"))
        assertEquals(none, a("#a,"))
    }

    @Test fun mostKeysHaveAnchors() {
        val keys = JSONArray(rules.keysJson)
        assertEquals(rules.keys.size, keys.length())
        var anchored = 0
        for (i in 0 until keys.length()) {
            val k = keys.getJSONArray(i)
            assertEquals(rules.keys[i], k.getString(0))
            if (k.length() > 1) anchored++
            for (j in 1 until k.length()) {
                val name = k.getString(j)
                assertTrue("$name in ${k.getString(0)}", k.getString(0).contains(name.removePrefix("#").removePrefix("."), ignoreCase = true))
            }
        }
        assertTrue("$anchored of ${keys.length()} keys have anchors", anchored > keys.length() * 8 / 10)
    }
}
