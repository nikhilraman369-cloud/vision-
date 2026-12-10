package ai.nexus.core

import java.io.File
import kotlin.test.Test
import kotlin.test.fail

/**
 * Android's regex engine (ICU) is stricter than desktop Java: an unescaped `}` (or a `{` that isn't a quantifier)
 * compiles fine in these tests but throws on the phone and closes the app. This scans every regex literal in the
 * code for that mistake, so it can never reach the phone again.
 */
class AndroidRegexTest {
    private val literal = Regex("(?:Regex|rx|toRegex|Pattern\\.compile)\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")

    /** Kotlin string literal → the regex text the engine sees. */
    private fun unescape(s: String): String {
        val out = StringBuilder(); var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                val n = s[i + 1]
                when (n) { 'n' -> out.append('\n'); 't' -> out.append('\t'); '\\' -> out.append('\\'); '"' -> out.append('"'); '$' -> out.append('$'); 'u' -> { out.append(s.substring(i, i + 6)); i += 6; continue } else -> out.append('\\').append(n) }
                i += 2; continue
            }
            out.append(c); i++
        }
        return out.toString()
    }

    /** Problems ICU would reject: `}` or `{` used literally without a backslash, outside a [...] class. */
    private fun braceProblems(p: String): String? {
        var inClass = false; var i = 0
        while (i < p.length) {
            val c = p[i]
            when {
                c == '\\' -> {
                    // \p{L}, \P{Mn}, \x{41}, \N{…}: the braces belong to the escape.
                    if (i + 2 < p.length && p[i + 1] in "pPxN" && p[i + 2] == '{') { val close = p.indexOf('}', i + 2); i = if (close < 0) p.length else close + 1; continue }
                    i += 2; continue
                }
                inClass -> { if (c == ']') inClass = false }
                c == '[' -> inClass = true
                c == '{' -> {
                    val close = p.indexOf('}', i)
                    val body = if (close > i) p.substring(i + 1, close) else ""
                    if (close < 0 || !Regex("\\d+(,\\d*)?").matches(body)) return "literal '{' at $i"
                    i = close + 1; continue
                }
                c == '}' -> return "literal '}' at $i"
            }
            i++
        }
        return null
    }

    @Test fun everyRegexIsValidOnAndroid() {
        val roots = listOf(File("src/main/kotlin"), File("../app/src/main/java")).filter { it.exists() }
        val bad = ArrayList<String>()
        for (root in roots) root.walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            val src = f.readText()
            for (m in literal.findAll(src)) {
                val p = unescape(m.groupValues[1])
                if (p.contains("\${") || Regex("(?<!\\\\)\\$[a-zA-Z]").containsMatchIn(m.groupValues[1].replace("\\\\$", ""))) continue
                braceProblems(p)?.let { bad += "${f.path}:${src.substring(0, m.range.first).count { it == '\n' } + 1}: $it in /$p/" }
            }
        }
        if (bad.isNotEmpty()) fail("Regexes that would crash on Android:\n" + bad.joinToString("\n"))
    }
}
