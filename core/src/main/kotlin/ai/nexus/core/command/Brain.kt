package ai.nexus.core.command

import ai.nexus.core.text.Tok
import ai.nexus.core.text.Words

/** What one utterance asks for: one or more commands, in order. */
data class Plan(val heard: String, val commands: List<Command>) {
    val isEmpty: Boolean get() = commands.isEmpty()
}

/**
 * Understanding: cleans what was heard, splits "do this and then that", matches each part against the
 * [Phrasebook], and never gives up - anything unmatched becomes an [Act.ANYTHING] the executor will tap, open or search.
 */
class Brain(val world: World) {
    val directory = Directory(world)
    private val matcher = Matcher(directory) { world.now() }

    fun understand(heard: String): Plan {
        val text = heard.trim()
        val toks = Words.normalize(text)
        if (toks.isEmpty()) return Plan(text, emptyList())
        return Plan(text, utterance(text, toks))
    }

    /** All readings of one clause, best first (debugging and tests). */
    fun readings(heard: String, limit: Int = 5): List<Command> = matcher.ranked(heard, Words.normalize(heard), limit)

    private val joins: List<List<String>> = listOf(
        "and then", "and after that", "after that", "and also", "then", "and", "also", "aur phir", "aur fir", "aur", "phir", "fir",
        "uske baad", "afterwards", "and afterwards", "plus",
    ).map { it.split(' ') }.sortedByDescending { it.size }

    private fun utterance(raw: String, toks: List<Tok>): List<Command> {
        val whole = matcher.best(raw, toks)
        // Try splitting at each joining word, left to right.
        var i = 1
        while (i < toks.size - 1) {
            val join = joins.firstOrNull { j -> i + j.size < toks.size && j.indices.all { toks[i + it].w == j[it] } }
            if (join == null) { i++; continue }
            val wholeSpans = whole == null || whole.slots.values.any { it.kind.free && it.from <= i && it.to > i }
            if (wholeSpans) {
                val left = toks.subList(0, i)
                val right = toks.subList(i + join.size, toks.size)
                val l = matcher.best(raw, left)
                if (l != null && right.isNotEmpty()) {
                    val r = utterance(raw, stripLead(right))
                    if (r.isNotEmpty() && r.none { it.fallback } && startsCommand(right, r.first())) return listOf(l) + r
                }
            }
            i += join.size
        }
        return listOf(whole ?: fallback(raw, toks))
    }

    /** The right side of "… and …" must be a real command of its own, not part of a message or a song name. */
    private fun startsCommand(right: List<Tok>, cmd: Command): Boolean {
        val t = cmd.template ?: return false
        // A bare slot ("{app}", "{n}", "{page}") on its own is too weak to split on.
        if (t.trim().matches(Regex("""^\{[a-z:]+}(\s*=>.*)?$"""))) return false
        return right.isNotEmpty()
    }

    private fun stripLead(t: List<Tok>): List<Tok> {
        var r = t
        while (r.isNotEmpty() && r[0].w in setOf("please", "also", "then", "and", "just", "now")) r = r.drop(1)
        return r
    }

    private fun fallback(raw: String, toks: List<Tok>): Command {
        val words = toks.map { it.w }
        val text = Words.span(raw, toks, 0, toks.size)
        directory.findApp(words)?.let { (app, conf) ->
            if (conf >= 0.85) return Command(Act.OPEN_APP, mapOf("app" to Value(Kind.APP, text, words, conf, 0, toks.size, key = app.pkg, app = app)), heard = text, fallback = true)
        }
        return Command(Act.ANYTHING, mapOf("query" to Value(Kind.QUERY, text, words, 0.0, 0, toks.size)), heard = text, fallback = true)
    }
}
