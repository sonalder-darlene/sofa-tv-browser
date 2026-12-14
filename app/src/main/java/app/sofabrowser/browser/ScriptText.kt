package app.sofabrowser.browser

/**
 * Sofa's page scripts as they are injected: without the comments and indentation that explain them in the source.
 * Every frame of every page gets them, so the text is parsed once per frame.
 */
object ScriptText {

    /**
     * [script] without its comment lines, block comments that start a line, blank lines and the spaces around lines.
     * Every line break between code stays, so automatic semicolons can't change, and nothing inside a line changes
     * (a comment after code stays): strings and regular expressions can't span lines in JavaScript, so they are
     * untouched. Template literals and line continuations can, so a script with a backtick or a line ending in a
     * backslash is returned as it is.
     */
    fun compact(script: String): String {
        if ('`' in script) return script
        val lines = script.lines()
        if (lines.any { it.trimEnd().endsWith('\\') }) return script
        // A block comment that opens after code and runs on to later lines isn't followed here: leave those alone too.
        if (lines.any { line ->
                val t = line.trim()
                val open = t.lastIndexOf("/*")
                open > 0 && t.indexOf("*/", open + 2) < 0
            }) return script
        val out = StringBuilder(script.length)
        var inComment = false
        for (raw in lines) {
            var line = raw.trim()
            if (inComment) {
                val end = line.indexOf("*/")
                if (end < 0) continue
                inComment = false
                line = line.substring(end + 2).trim()
            }
            // A block comment at the start of a line, possibly with code after it, or another after that.
            while (line.startsWith("/*")) {
                val end = line.indexOf("*/", 2)
                if (end < 0) { inComment = true; line = ""; break }
                line = line.substring(end + 2).trim()
            }
            if (line.isEmpty() || line.startsWith("//")) continue
            if (out.isNotEmpty()) out.append('\n')
            out.append(line)
        }
        // An unclosed comment would have swallowed the rest; leave such a script alone.
        return if (inComment) script else out.toString()
    }
}
