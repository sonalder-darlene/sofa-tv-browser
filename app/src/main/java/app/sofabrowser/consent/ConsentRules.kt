package app.sofabrowser.consent

import org.json.JSONArray
import org.json.JSONObject
import java.util.regex.Pattern

/**
 * The rules of DuckDuckGo's autoconsent (its `compact-rules.json`), cut down per frame before they are sent in.
 *
 * Every frame asks for its rules once it starts. Sending the whole set (700 KB) to every frame would be too much for
 * a TV, so this does what autoconsent's own `filterCompactRules` does (lib/encoding.ts): a page gets the generic rules
 * plus the rules written for its own address; a frame inside a page gets only the rules made for frames, and only those
 * whose address matches. Strings no kept rule uses are blanked, so the indices of the rest stay valid. The output is
 * the same as autoconsent's for the same input; ConsentRulesTest checks that against the original.
 *
 * Each rule is kept as its JSON text, so a frame's answer is put together, not serialised again.
 */
class ConsentRules private constructor(
    private val version: Int,
    private val strings: List<String>,
    private val rules: List<Rule>,
    private val generic: IntRange,
    private val frame: IntRange,
    private val specific: IntRange,
    private val genericStringEnd: Int,
    private val frameStringEnd: Int,
) {
    /**
     * One rule. [keys] are the selectors its detection starts with ("this element exists", "is visible", or any of
     * several): the rule can't apply to a page without one of those elements, so a page is only sent the rule once it
     * has one. Empty when its detection starts otherwise.
     */
    class Rule(
        val name: String, val json: String, private val urlPattern: String, val runContext: Int, val stringIds: IntArray,
        val keys: List<String>,
    ) {
        // JavaScript and Java regular expressions differ at the edges: one Java can't read matches nothing.
        private val regex: Pattern? by lazy { runCatching { Pattern.compile(urlPattern) }.getOrNull() }

        fun runsIn(url: String, mainFrame: Boolean): Boolean {
            if (mainFrame && runContext == 1) return false
            if (!mainFrame && runContext in NOT_IN_FRAMES) return false
            if (urlPattern.isEmpty()) return true
            return regex?.matcher(url)?.find() == true
        }
    }

    /** A frame's rules: the rules, and the strings by index ("" for those none of the rules uses). */
    class Filtered(val version: Int, val rules: List<Rule>, val strings: List<String>) {
        fun toJson(): String = buildString(rules.sumOf { it.json.length } + strings.sumOf { it.length + 3 } + 32) {
            append("{\"v\":").append(version).append(",\"s\":[")
            strings.forEachIndexed { i, s -> if (i > 0) append(','); append(JSONObject.quote(s)) }
            append("],\"r\":[")
            rules.forEachIndexed { i, r -> if (i > 0) append(','); append(r.json) }
            append("]}")
        }
    }

    /**
     * The selectors generic rules start with, each once and in a fixed order. A page watches for them and reports the
     * ones it has by index ([forKeys]); most pages have none.
     */
    val keys: List<String> by lazy { slice(generic).flatMap { it.keys }.distinct() }

    /**
     * [keys] as JSON, sent once to each page: for each, the selector and its anchors ([anchorsOf]), names the page
     * can find by hash lookup before it runs the selector.
     */
    val keysJson: String by lazy { JSONArray(keys.map { JSONArray(listOf(it) + anchorsOf(it)) }).toString() }

    /** The generic rules a page gets at once: those whose detection doesn't start with a selector. */
    private val unkeyed: List<Rule> by lazy { slice(generic).filter { it.keys.isEmpty() } }

    /** The start answer for most pages: those no site-specific rule is written for. Made once. */
    private val unkeyedOnly: String by lazy { clearUnused(unkeyed, strings).toJson() }

    /** autoconsent's own choice of rules for a frame (`filterCompactRules`); Sofa sends them in two steps, see [forFrame]. */
    fun filter(url: String, mainFrame: Boolean): Filtered {
        if (!mainFrame) return clearUnused(slice(frame).filter { it.runsIn(url, false) }, strings.subList(0, frameStringEnd))
        val specificRules = slice(specific).filter { it.runsIn(url, true) }
        if (specificRules.isEmpty()) return Filtered(version, slice(generic), strings.subList(0, genericStringEnd))
        return clearUnused(slice(generic) + specificRules, strings)
    }

    /**
     * The rules a frame starts with, as the JSON the engine takes in `initResp.rules.compact`. A frame inside a page
     * gets all of [filter]'s (frame rules are few). A page gets the generic rules without a key and the rules written
     * for its address; the keyed generic rules, 9 in 10 of them, follow only when the page has their element
     * ([forKeys]). Building objects for all of them cost a page about 8 MB.
     */
    fun forFrame(url: String, mainFrame: Boolean): String {
        if (!mainFrame) return filter(url, false).toJson()
        val specificRules = slice(specific).filter { it.runsIn(url, true) }
        if (specificRules.isEmpty()) return unkeyedOnly
        return clearUnused(unkeyed + specificRules, strings).toJson()
    }

    /** The generic rules for the [keys] a page found, by index; indices out of range are ignored. */
    fun forKeys(found: Collection<Int>): String {
        val wanted = found.mapNotNullTo(HashSet()) { keys.getOrNull(it) }
        return clearUnused(slice(generic).filter { r -> r.keys.any { it in wanted } }, strings).toJson()
    }

    private fun slice(range: IntRange) = if (range.isEmpty()) emptyList() else rules.subList(range.first, range.last + 1)

    private fun clearUnused(kept: List<Rule>, from: List<String>): Filtered {
        val used = HashSet<Int>()
        for (r in kept) for (id in r.stringIds) used += id
        val end = (used.maxOrNull() ?: -1) + 1
        return Filtered(version, kept, List(minOf(end, from.size)) { if (it in used) from[it] else "" })
    }

    companion object {
        private val NOT_IN_FRAMES = setOf(20, 22, 10, 12)
        private const val NAME_CHAR = """\w -￿-"""
        private const val NAME = """-?[A-Za-z_ -￿][$NAME_CHAR]*"""
        private val ID = Regex("#($NAME)")
        private val CLASS = Regex("""\.($NAME)""")
        /** A custom element: its name has a hyphen, and the site chose it. Plain tags are on every page. */
        private val CUSTOM_TAG = Regex("""(?:^|[\s>+~])([A-Za-z][\w -￿]*-[$NAME_CHAR]*)""")
        /** Rule step keys whose value is an index into the strings (lib/encoding.ts, compactedRuleSteps). */
        private val STRING_KEYS = listOf("e", "v", "c", "k", "w", "wv", "h", "cc")

        /**
         * Names one of which the page must have for [selector] to match: per alternative (the selector list's parts),
         * an id (`#x`), else a class (`.x`), else a custom element (`x-y`), from any compound but never from inside
         * brackets or parentheses (so not from `:not()`). Each can be found by hash lookup, much cheaper than running
         * a long selector over a large page. Empty when an alternative has none, or when the selector is one this
         * doesn't read (escapes, namespaces, unbalanced brackets or quotes): the page then runs the selector itself.
         */
        internal fun anchorsOf(selector: String): List<String> {
            val anchors = mutableListOf<String>()
            for (alternative in alternatives(selector) ?: return emptyList()) {
                val flat = outside(alternative)
                anchors += ID.find(flat)?.let { "#" + it.groupValues[1] }
                    ?: CLASS.find(flat)?.let { "." + it.groupValues[1] }
                    ?: CUSTOM_TAG.find(flat)?.let { it.groupValues[1].lowercase() }
                    ?: return emptyList()
            }
            return anchors.distinct()
        }

        /** [selector] split at the commas outside brackets, parentheses and quotes; null if it isn't read safely. */
        private fun alternatives(selector: String): List<String>? {
            if ('\\' in selector || '|' in selector) return null
            val parts = mutableListOf<String>()
            var depth = 0
            var quote: Char? = null
            var start = 0
            for ((i, c) in selector.withIndex()) when {
                quote != null -> if (c == quote) quote = null
                c == '"' || c == '\'' -> quote = c
                c == '(' || c == '[' -> depth++
                c == ')' || c == ']' -> if (--depth < 0) return null
                c == ',' && depth == 0 -> { parts += selector.substring(start, i).trim(); start = i + 1 }
            }
            if (depth != 0 || quote != null) return null
            parts += selector.substring(start).trim()
            return parts.takeIf { it.none(String::isEmpty) }
        }

        /** [alternative] without what is inside brackets, parentheses and quotes; each group leaves a space. */
        private fun outside(alternative: String): String = buildString {
            var depth = 0
            var quote: Char? = null
            for (c in alternative) when {
                quote != null -> if (c == quote) quote = null
                c == '"' || c == '\'' -> quote = c
                c == '(' || c == '[' -> depth++
                c == ')' || c == ']' -> { depth--; if (depth == 0) append(' ') }
                depth == 0 -> append(c)
            }
        }

        /** Reads `compact-rules.json` with its index; throws if it isn't one. */
        fun parse(text: String): ConsentRules {
            val o = JSONObject(text)
            val s = o.getJSONArray("s")
            val r = o.getJSONArray("r")
            val index = o.getJSONObject("index")
            fun range(name: String) = index.getJSONArray(name).let { it.getInt(0) until it.getInt(1) }
            val rules = List(r.length()) { i ->
                val rule = r.getJSONArray(i)
                val ids = ArrayList<Int>()
                rule.optJSONArray(5)?.let { p -> for (j in 0 until p.length()) ids += p.getInt(j) }
                for (part in 6..9) rule.optJSONArray(part)?.let { collect(it, ids) }
                Rule(rule.getString(1), rule.toString(), rule.optString(3), rule.optInt(4), ids.toIntArray(), keysOf(rule, s))
            }
            return ConsentRules(
                version = o.getInt("v"),
                strings = List(s.length()) { s.optString(it) },
                rules = rules,
                generic = range("genericRuleRange"),
                frame = range("frameRuleRange"),
                specific = range("specificRuleRange"),
                genericStringEnd = index.getInt("genericStringEnd"),
                frameStringEnd = index.getInt("frameStringEnd"),
            )
        }

        /**
         * The selectors of [rule]'s first detection step when that step needs an element to be there: a plain "exists"
         * or "visible" step (not optional, not negated, not "none visible"), or "any" of several such steps. Detection
         * stops at the first step that fails (`_runRulesSequentially`), so without one of those elements the rule can't
         * apply. XPath is left out (the page's watcher checks CSS selectors only): a rule that needs one starts at once.
         */
        internal fun keysOf(rule: JSONArray, s: JSONArray): List<String> =
            rule.optJSONArray(6)?.optJSONObject(0)?.let { stepKeys(it, s) }.orEmpty()

        /** The selectors one of which [step] needs, or null if it can pass without any. */
        private fun stepKeys(step: JSONObject, s: JSONArray): List<String>? {
            if (step.optBoolean("negated") || step.optBoolean("optional")) return null
            step.optJSONArray("any")?.let { any ->
                if (any.length() == 0) return null
                val each = (0 until any.length()).map { stepKeys(any.optJSONObject(it) ?: return null, s) ?: return null }
                return each.flatten().distinct()
            }
            val visible = step.optString("check") != "none"
            val selector = when {
                step.has("e") -> s.opt(step.optInt("e", -1))
                step.has("v") && visible -> s.opt(step.optInt("v", -1))
                step.has("exists") -> step.opt("exists")
                step.has("visible") && visible -> step.opt("visible")
                else -> null
            }.let {
                // A chain (into a shadow root or a frame) starts from an element of the page itself.
                if (it is JSONArray) it.opt(0) else it
            } as? String ?: return null
            return listOf(selector).takeIf { selector.isNotBlank() && !selector.startsWith("xpath/") }
        }

        private fun collect(steps: JSONArray, into: MutableList<Int>) {
            for (i in 0 until steps.length()) collectStep(steps.optJSONObject(i) ?: continue, into)
        }

        private fun collectStep(step: JSONObject, into: MutableList<Int>) {
            for (key in STRING_KEYS) if (step.has(key)) step.optInt(key, -1).takeIf { it >= 0 }?.let { into += it }
            step.optJSONObject("if")?.let { collectStep(it, into) }
            step.optJSONArray("then")?.let { collect(it, into) }
            step.optJSONArray("else")?.let { collect(it, into) }
            step.optJSONArray("any")?.let { collect(it, into) }
        }
    }
}
