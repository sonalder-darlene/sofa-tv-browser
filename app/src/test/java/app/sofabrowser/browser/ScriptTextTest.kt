package app.sofabrowser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

class ScriptTextTest {

    /** The page scripts as their Kotlin sources write them, with stand-ins for the values filled in at run time. */
    private val scripts: Map<String, String> by lazy {
        listOf(
            "adblock/InPageBlocking.kt" to "private fun script(key: PageKey) = \"\"\"",
            "browser/PageDownloads.kt" to "private fun clickScript(key: PageKey) = \"\"\"",
            "browser/VideoControls.kt" to "private fun script(key: PageKey, panelScale: Double) = \"\"\"",
        ).associate { (file, start) ->
            val src = source("app/sofabrowser/$file")
            val from = src.indexOf(start)
            assertTrue("$start in $file", from >= 0)
            val body = src.substring(from + start.length, src.indexOf("\n\"\"\".trimIndent()", from))
            file to body.replace(Regex("""\$\{JSONObject\.quote\([^)]*\)\}"""), "\"k\"")
                .replace(Regex("""\$[a-zA-Z]+"""), "1").trimIndent()
        }
    }

    private fun source(path: String): String =
        listOf(File("src/main/java/$path"), File("app/src/main/java/$path")).first { it.isFile }.readText()

    @Test
    fun theScriptsLoseTheirCommentsAndIndentation() {
        for ((name, s) in scripts) {
            val c = ScriptText.compact(s)
            println("ScriptText $name: ${s.length} -> ${c.length} characters")
            assertTrue("$name shrinks", c.length < s.length)
            assertTrue(name, c.lines().none { it.startsWith(" ") || it.startsWith("//") || it.isEmpty() })
        }
    }

    @Test
    fun theScriptsKeepEveryTokenAndEveryLineBreakBetweenThem() {
        for ((name, s) in scripts) {
            val before = tokens(s)
            val after = tokens(ScriptText.compact(s))
            assertEquals(name, before.size, after.size)
            before.zip(after).forEachIndexed { i, (a, b) -> assertEquals("$name token $i", a, b) }
        }
    }

    @Test
    fun theScriptsStillParse() {
        val node = System.getenv("SOFA_NODE")?.takeIf { File(it).canExecute() }
        assumeTrue("set SOFA_NODE to a node binary to run this", node != null)
        for ((name, s) in scripts) {
            val f = File.createTempFile("sofa-script", ".js").apply { writeText(ScriptText.compact(s)); deleteOnExit() }
            val p = ProcessBuilder(node, "--check", f.path).redirectErrorStream(true).start()
            val output = p.inputStream.bufferedReader().readText()
            assertTrue("$name: node didn't finish", p.waitFor(30, TimeUnit.SECONDS))
            assertEquals("$name: $output", 0, p.exitValue())
            f.delete()
        }
    }

    @Test
    fun smallCases() {
        assertEquals("a()\nb()", ScriptText.compact("  a()\n\n  // note\n  b()  "))
        assertEquals("x\ny", ScriptText.compact("x\n/* one\n   two */\ny"))
        assertEquals("x\ny", ScriptText.compact("x\n/* c */ y"))
        // Line breaks stay: without them "return\nvalue" would mean something else.
        assertEquals("return\n1", ScriptText.compact("return\n  // why\n  1"))
        // A comment after code stays, and so does anything that looks like one inside a string.
        assertEquals("u = 'http://a' // address", ScriptText.compact("  u = 'http://a' // address"))
        // Scripts the line-by-line reading can't follow are left as they are.
        for (s in listOf("a = `x\n  // y`", "s = 'a\\\n  b'", "x = 1; /* starts\n/* b */ y = 2;", "/* never closed\nx")) {
            assertEquals(s, ScriptText.compact(s))
        }
    }

    /** A token of a script, with whether a line break comes before it. */
    private data class Token(val text: String, val newlineBefore: Boolean)

    /**
     * Enough of JavaScript's lexical grammar for Sofa's scripts: comments (one with a line break counts as one),
     * strings, regular expressions after an operator or keyword, words and single punctuation characters.
     */
    private fun tokens(s: String): List<Token> {
        val out = ArrayList<Token>()
        var i = 0
        var newline = false
        fun regexAllowed(): Boolean {
            val prev = out.lastOrNull()?.text ?: return true
            return prev in setOf("return", "typeof", "case", "do", "else", "in", "of", "new", "delete", "void", "throw") ||
                prev.length == 1 && prev[0] in "(,=:[!&|?{};+-*%<>~^"
        }
        while (i < s.length) {
            val c = s[i]
            when {
                c == '\n' -> { newline = true; i++ }
                c.isWhitespace() -> i++
                s.startsWith("//", i) -> { while (i < s.length && s[i] != '\n') i++ }
                s.startsWith("/*", i) -> {
                    val end = s.indexOf("*/", i + 2)
                    if ('\n' in s.substring(i, end)) newline = true
                    i = end + 2
                }
                c == '\'' || c == '"' -> {
                    var j = i + 1
                    while (s[j] != c) j += if (s[j] == '\\') 2 else 1
                    out += Token(s.substring(i, j + 1), newline); newline = false; i = j + 1
                }
                c == '/' && regexAllowed() -> {
                    var j = i + 1
                    var inClass = false
                    while (inClass || s[j] != '/') {
                        when (s[j]) { '\\' -> j++; '[' -> inClass = true; ']' -> inClass = false }
                        j++
                    }
                    j++
                    while (j < s.length && s[j].isLetter()) j++
                    out += Token(s.substring(i, j), newline); newline = false; i = j
                }
                c.isLetterOrDigit() || c == '_' || c == '$' -> {
                    var j = i
                    while (j < s.length && (s[j].isLetterOrDigit() || s[j] == '_' || s[j] == '$' || s[j] == '.' && s[i].isDigit())) j++
                    out += Token(s.substring(i, j), newline); newline = false; i = j
                }
                else -> { out += Token(c.toString(), newline); newline = false; i++ }
            }
        }
        return out
    }
}
